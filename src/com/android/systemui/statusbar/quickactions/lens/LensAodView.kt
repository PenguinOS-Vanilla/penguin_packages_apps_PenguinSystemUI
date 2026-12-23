/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The ring on the always-on display: it breathes in the newest notification's colour, and every
 * other app is a dot around the lens. It rests between notifications and shifts every minute, so
 * it neither keeps the phone awake nor burns in.
 */
class LensAodView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var colors: List<Int> = emptyList()
    private var minute = 0
    private var time = 0f
    private var animator: ValueAnimator? = null

    fun show(colors: List<Int>) {
        if (colors == this.colors) return
        this.colors = colors
        breathe()
    }

    fun nudge() {
        minute++
        invalidate()
    }

    private fun breathe() {
        animator?.cancel()
        animator =
            ValueAnimator.ofFloat(0f, BREATHS * BREATH_SECONDS).apply {
                duration = BREATHE_MILLIS
                interpolator = LinearInterpolator()
                addUpdateListener {
                    time = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val newest = colors.firstOrNull() ?: return
        val origin = lensOrigin()
        if (origin.virtual) return
        val breath = 0.5f - 0.5f * cos(time / BREATH_SECONDS * 2f * PI.toFloat())
        val resting = time >= BREATHS * BREATH_SECONDS
        val glow = if (resting) REST else 0.35f + 0.65f * breath
        val shift = (minute % 3 - 1) * density * 0.5f
        val radius = origin.radius * (16f / 11f) + shift
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * (1.6f + if (resting) 0f else breath)
        paint.color = newest
        paint.alpha = (glow * 255).toInt()
        canvas.drawCircle(origin.x, origin.y, radius, paint)

        paint.style = Paint.Style.FILL
        val others = colors.drop(1).take(MAX_DOTS)
        val turn = time / ORBIT_SECONDS * 360f + minute * 30f
        val orbit = minOf(origin.radius * (25f / 11f), origin.y - density * 3f) + shift
        others.forEachIndexed { index, color ->
            val angle = Math.toRadians((-90f + turn + index * 360f / others.size).toDouble())
            paint.color = color
            paint.alpha = if (resting) 190 else 255
            canvas.drawCircle(
                origin.x + orbit * cos(angle).toFloat(),
                origin.y + orbit * sin(angle).toFloat(),
                density * 2.6f,
                paint,
            )
        }
    }

    companion object {
        private const val BREATH_SECONDS = 2.8f
        private const val BREATHS = 3
        private const val ORBIT_SECONDS = 9f
        private const val MAX_DOTS = 5
        private const val REST = 0.6f
        private const val SAMPLE = 24
        const val BREATHE_MILLIS = 8_400L

        /** The colour an app icon reads as: its most vivid pixels, lifted to glow on black. */
        fun colorOf(icon: Drawable): Int {
            val bitmap = Bitmap.createBitmap(SAMPLE, SAMPLE, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, SAMPLE, SAMPLE)
            icon.draw(Canvas(bitmap))
            val hsv = FloatArray(3)
            var x = 0f
            var y = 0f
            var weight = 0f
            for (py in 0 until SAMPLE) for (px in 0 until SAMPLE) {
                val pixel = bitmap.getPixel(px, py)
                if (Color.alpha(pixel) < 128) continue
                Color.colorToHSV(pixel, hsv)
                val vivid = hsv[1] * hsv[1] * hsv[2]
                val hue = Math.toRadians(hsv[0].toDouble())
                x += vivid * cos(hue).toFloat()
                y += vivid * sin(hue).toFloat()
                weight += vivid
            }
            bitmap.recycle()
            if (weight < SAMPLE * SAMPLE * 0.02f) return 0xFFD9DCE4.toInt()
            val hue = (Math.toDegrees(atan2(y, x).toDouble()).toFloat() + 360f) % 360f
            return Color.HSVToColor(floatArrayOf(hue, 0.7f, 1f))
        }
    }
}
