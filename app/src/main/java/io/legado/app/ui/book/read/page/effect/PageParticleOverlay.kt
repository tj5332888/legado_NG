package io.legado.app.ui.book.read.page.effect

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.withSave
import io.legado.app.help.config.ReadPageEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deterministic particle layer shared by the GPU shader path and the software Canvas fallback.
 * Positions are generated once from fixed seeds, so dragging back and forth never jitters.
 */
internal class PageParticleOverlay {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sakura by lazy { seededField(115, 1923) }
    private val snow by lazy { seededField(170, 3301) }
    private val stars by lazy { seededField(135, 808) }

    fun draw(canvas: Canvas, kind: ReadPageEffect, p: Float, night: Boolean) {
        if (p <= 0f || p >= 1f) return
        val w = canvas.width.toFloat().takeIf { it > 0f } ?: return
        val h = canvas.height.toFloat().takeIf { it > 0f } ?: return
        val data = when (kind) {
            ReadPageEffect.SAKURA -> sakura
            ReadPageEffect.SNOW -> snow
            ReadPageEffect.STARS -> stars
            else -> return
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.ROUND
        when (kind) {
            ReadPageEffect.SAKURA -> drawSakura(canvas, data, w, h, p, night)
            ReadPageEffect.SNOW -> drawSnow(canvas, data, w, h, p, night)
            else -> drawStars(canvas, data, w, h, p, night)
        }
    }

    private fun drawSakura(canvas: Canvas, data: FloatArray, w: Float, h: Float, p: Float, night: Boolean) {
        val scale = w / 360f
        var i = 0
        while (i < data.size) {
            val x0 = data[i]
            val y0 = data[i + 1]
            val sizeF = data[i + 2]
            val phase = data[i + 3]
            val spin = data[i + 4]
            val life = (p - phase * 0.35f) / 0.65f
            if (life > 0f && life < 1f) {
                val envelope = sin(PI.toFloat() * life)
                val cx = (x0 - 0.15f + life * 0.42f + 0.04f * sin(life * 6.28f + phase * 12f)) * w
                val cy = (y0 - 0.12f + life * 0.52f + 0.03f * cos(life * 5.4f + phase * 9f)) * h
                val r = (5.5f + sizeF * 8f) * scale
                val alpha = (envelope * (if (night) 235 else 220)).toInt().coerceIn(0, 255)
                paint.color = if ((i / STRIDE) % 3 == 0) 0xFFFFE0EA.toInt() else if (night) 0xFFF7A8C4.toInt() else 0xFFF29BB8.toInt()
                paint.alpha = alpha
                canvas.withSave {
                    rotate(phase * 360f + life * (70f + spin * 160f), cx, cy)
                    canvas.drawOval(cx - r, cy - r * .68f, cx + r, cy + r * .68f, paint)
                }
            }
            i += STRIDE
        }
        paint.alpha = 255
    }

    private fun drawSnow(canvas: Canvas, data: FloatArray, w: Float, h: Float, p: Float, night: Boolean) {
        val scale = w / 360f
        var i = 0
        while (i < data.size) {
            val x0 = data[i]
            val y0 = data[i + 1]
            val sizeF = data[i + 2]
            val phase = data[i + 3]
            val spin = data[i + 4]
            val life = (p - phase * 0.35f) / 0.65f
            if (life > 0f && life < 1f) {
                val envelope = sin(PI.toFloat() * life)
                val cx = (x0 + 0.08f * life + 0.045f * sin(life * 7f + spin * 15f)) * w
                val cy = (y0 - 0.18f + life * 0.55f) * h
                val r = (2.6f + sizeF * 5.4f) * scale
                // soft cool halo keeps snow visible on light paper backgrounds too
                paint.color = if (night) 0x66B8E4FF else 0x55A8D0EE
                paint.alpha = (envelope * 150).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, r * 1.75f, paint)
                paint.color = if (night) 0xFFF4FBFF.toInt() else 0xFFFFFFFF.toInt()
                paint.alpha = (envelope * 245).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, r, paint)
            }
            i += STRIDE
        }
        paint.alpha = 255
    }

    private fun drawStars(canvas: Canvas, data: FloatArray, w: Float, h: Float, p: Float, night: Boolean) {
        val scale = w / 360f
        var i = 0
        while (i < data.size) {
            val x0 = data[i]
            val y0 = data[i + 1]
            val sizeF = data[i + 2]
            val phase = data[i + 3]
            val spin = data[i + 4]
            val life = (p - phase * 0.35f) / 0.65f
            if (life > 0f && life < 1f) {
                val envelope = sin(PI.toFloat() * life)
                val twinkle = 0.65f + 0.35f * sin(life * 28f + phase * 40f)
                val cx = (x0 + 0.12f * life) * w
                val cy = (y0 + 0.22f * life) * h
                val r = (5f + sizeF * 10f) * scale
                val gold = (i / STRIDE) % 3 != 0
                paint.color = if (gold) (if (night) 0xFFFFE08A.toInt() else 0xFFF0B23A.toInt()) else (if (night) 0xFFAEEFFF.toInt() else 0xFF55B4D9.toInt())
                paint.alpha = (envelope * twinkle * 245).toInt().coerceIn(0, 255)
                // short motion trail plus cross glint
                paint.strokeWidth = (1.3f * scale).coerceAtLeast(1f)
                paint.style = Paint.Style.STROKE
                canvas.drawLine(cx - r * 1.5f, cy - r * 2.1f, cx, cy, paint)
                canvas.drawLine(cx - r * .55f, cy, cx + r * .55f, cy, paint)
                canvas.drawLine(cx, cy - r * .55f, cx, cy + r * .55f, paint)
                paint.style = Paint.Style.FILL
                paint.alpha = (envelope * twinkle * 255).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, r * .18f, paint)
            }
            i += STRIDE
        }
        paint.alpha = 255
    }

    private fun seededField(count: Int, seed: Int): FloatArray {
        val rng = Random(seed)
        return FloatArray(count * STRIDE) { rng.nextFloat() }
    }

    private companion object {
        const val STRIDE = 5
    }
}
