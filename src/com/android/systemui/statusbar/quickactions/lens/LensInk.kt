/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader

/** Ink poured out of the lens: the hole, a drop and a card, melted together where they are close. */
class LensInk {
    private val shader = RuntimeShader(INK)
    private val paint = Paint().apply { shader = this@LensInk.shader }

    fun draw(
        canvas: Canvas,
        origin: LensOrigin,
        holeRadius: Float,
        dropY: Float,
        dropRadius: Float,
        card: RectF,
        corner: Float,
    ) {
        // Shapes on top of each other would swell, so they only melt once they have moved apart.
        val reach = origin.radius * 1.1f
        val apart = ((dropY - origin.y) / origin.radius).coerceIn(0f, 1f)
        val stretched =
            ((card.width() - origin.radius * 2.4f) / (origin.radius * 3f)).coerceIn(0f, 1f)
        shader.setFloatUniform("hole", origin.x, origin.y, holeRadius)
        shader.setFloatUniform("lens", origin.x, origin.y, if (origin.virtual) 0f else origin.radius)
        shader.setFloatUniform("drop", origin.x, dropY, dropRadius)
        shader.setFloatUniform("card", card.left, card.top, card.width(), card.height())
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("melt", (reach * apart).coerceAtLeast(0.01f))
        shader.setFloatUniform("cardMelt", (reach * minOf(apart, stretched)).coerceAtLeast(0.01f))
        val side = maxOf(card.width() / 2f, origin.radius * 2f) + reach
        val bottom = maxOf(card.bottom, dropY + dropRadius, origin.y + origin.radius) + reach
        canvas.drawRect(origin.x - side, 0f, origin.x + side, bottom, paint)
    }

    private companion object {
        const val INK =
            """
            uniform float3 hole;
            uniform float3 lens;
            uniform float3 drop;
            uniform float4 card;
            uniform float corner;
            uniform float melt;
            uniform float cardMelt;

            float circle(float2 p, float3 c) {
                return c.z <= 0.0 ? 10000.0 : length(p - c.xy) - c.z;
            }

            float box(float2 p) {
                if (card.z <= 1.0 || card.w <= 1.0) return 10000.0;
                float2 h = card.zw * 0.5;
                float2 q = abs(p - card.xy - h) - h + corner;
                return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - corner;
            }

            float smin(float a, float b, float k) {
                float h = max(k - abs(a - b), 0.0) / k;
                return min(a, b) - h * h * k * 0.25;
            }

            half4 main(float2 p) {
                float d = smin(circle(p, hole), circle(p, drop), melt);
                d = smin(d, box(p), cardMelt);
                d = min(d, circle(p, lens));
                return half4(0.0, 0.0, 0.0, clamp(0.5 - d, 0.0, 1.0));
            }
            """
    }
}
