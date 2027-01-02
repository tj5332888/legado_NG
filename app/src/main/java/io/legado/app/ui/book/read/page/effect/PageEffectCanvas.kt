package io.legado.app.ui.book.read.page.effect

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.core.graphics.withSave
import io.legado.app.help.config.ReadPageEffect
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/** Canvas equivalent for older devices, software screenshots and unsupported GPU programs. */
internal class PageEffectCanvas(
    private val first: Bitmap,
    private val second: Bitmap,
    private val paper: Int,
    private val night: Boolean,
) {
    private val w = first.width.toFloat()
    private val h = first.height.toFloat()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val mesh = FloatArray((ROWS + 1) * 4)
    private val colors = IntArray((ROWS + 1) * 2)
    private val irregular = Random(94).let { rng -> FloatArray(256) { rng.nextFloat() - .5f } }

    fun draw(canvas: Canvas, effect: ReadPageEffect, p: Float, grab: Float) {
        val lift = sin(PI * p).toFloat()
        if (effect.movesPaper) canvas.drawBitmap(second, 0f, 0f, null)
        when (effect) {
            ReadPageEffect.CURL -> curl(canvas, p, grab, lift)
            ReadPageEffect.GLIDE -> glide(canvas, p, grab, lift)
            ReadPageEffect.FAN -> fan(canvas, p, lift)
            ReadPageEffect.INK -> dissolve(canvas, p, grab, false)
            ReadPageEffect.FIREFLIES -> dissolve(canvas, p, grab, true)
            ReadPageEffect.LINES -> Unit
            ReadPageEffect.BLINDS -> blinds(canvas, p)
            ReadPageEffect.WAVE -> wave(canvas, p)
            ReadPageEffect.MOSAIC -> mosaic(canvas, p)
            ReadPageEffect.SAKURA, ReadPageEffect.SNOW, ReadPageEffect.STARS -> crossfade(canvas, p)
        }
    }

    private fun gradient(left: Float, right: Float, vararg stops: Int) =
        LinearGradient(left, 0f, right, 0f, stops, null, Shader.TileMode.CLAMP)

    private fun curl(c: Canvas, p: Float, grab: Float, lift: Float) {
        val x = (1f - p) * w
        val y = h * .5f
        val degrees = Math.toDegrees(atan((grab - .5) * 1.18 * smooth(0f, .28f, p) * (1 - p))).toFloat()
        val radius = (.098f * w * lift.coerceAtLeast(0f).pow(.77f)).coerceAtLeast(.1f)
        val reach = w + h
        c.withSave {
            rotate(degrees, x, y)
            fill.shader = gradient(x, x + radius * 1.9f, 0x51000000, 0x10000000, 0)
            drawRect(x, -reach, x + radius * 1.9f, reach, fill)
            clipRect(-reach, -reach, x, reach)
            rotate(-degrees, x, y)
            drawBitmap(first, 0f, 0f, null)
            rotate(degrees, x, y)
            scale(-1f, 1f, x + radius * .42f, y)
            rotate(-degrees, x, y)
            fill.shader = null
            fill.color = paper
            drawRect(0f, 0f, w, h, fill)
            fill.alpha = if (night) 22 else 41
            drawBitmap(first, 0f, 0f, fill)
            fill.alpha = 255
            clipRect(0f, 0f, w, h)
            rotate(degrees, x, y)
            scale(-1f, 1f, x + radius * .42f, y)
            fill.shader = gradient(x - radius * 2.8f, x, 0, 0x15000000, 0x0fffffff,
                if (night) 0x1affffff else 0x66fffcef, 0x44000000)
            drawRect(x - radius * 2.8f, -reach, x, reach, fill)
            fill.shader = null
        }
    }

    private fun glide(c: Canvas, p: Float, grab: Float, lift: Float) {
        for (i in 0..ROWS) {
            val u = i.toFloat() / ROWS
            val reach = exp(-((u - grab) * 3.45f).pow(2))
            val x = w * (1f - p + lift * (.092f - .147f * reach + .068f * (u - .5f) * (grab - .5f)))
            val j = i * 4
            mesh[j] = x
            mesh[j + 1] = u * h
            mesh[j + 2] = x + .11f * w
            mesh[j + 3] = u * h
            colors[i * 2] = (lift * 80).toInt() shl 24
            colors[i * 2 + 1] = 0
        }
        c.drawBitmapMesh(white, 1, ROWS, mesh, 0, colors, 0, fill)
        for (i in 0..ROWS) {
            val j = i * 4
            mesh[j + 2] = mesh[j]
            mesh[j] -= w * (1f + .035f * lift)
        }
        c.drawBitmapMesh(first, 1, ROWS, mesh, 0, null, 0, fill)
    }

    private fun fan(c: Canvas, p: Float, lift: Float) {
        val x = .14f * w
        val y = h + .52f * w
        val angle = atan((.86f - p) / (h / w * .5f + .52f)) + .55f * (1f - p).pow(5) - .19f * p.pow(5)
        val span = .465f * lift
        fun clip(a: Float, b: Float) {
            path.rewind()
            path.moveTo(x + y * tan(a) - .4f, 0f)
            path.lineTo(x + y * tan(b) + .4f, 0f)
            path.lineTo(x + (y - h) * tan(b) + .4f, h)
            path.lineTo(x + (y - h) * tan(a) - .4f, h)
            path.close()
            c.clipPath(path)
        }
        c.withSave {
            clip(-.8f, angle)
            drawBitmap(first, 0f, 0f, null)
        }
        repeat(10) { i ->
            val a = angle - span + i * span / 10f
            val strength = (i + .5f) / 10f
            c.withSave {
                clip(a, a + span / 10f)
                withSave {
                    rotate(-15.47f * span * strength * strength, x, y)
                    drawBitmap(first, 0f, 0f, null)
                }
                translate(x, y)
                rotate(a * 57.29578f)
                fill.alpha = (strength * 255).toInt()
                fill.shader = if (i % 2 == 0) gradient(0f, w * .17f * span, 0x25000000, 0x38ffffff)
                    else gradient(0f, w * .17f * span, 0x28ffffff, 0x38000000)
                drawRect(0f, -y, w * 2, 0f, fill)
                fill.shader = null
                fill.alpha = 255
            }
        }
    }

    private fun dissolve(c: Canvas, p: Float, grab: Float, lights: Boolean) {
        fun edge(i: Int): Float {
            val y = i / 255f
            if (lights) return w * PageInkSample.lightEdge(p, y, grab)
            return w * (1.305f - 1.61f * p + .074f * sin(y * 12) +
                .035f * sin(37 * y + 2) + .014f * sin(119 * y) + .026f * irregular[i])
        }
        fun sheet(bitmap: Bitmap, side: Float, shift: Float) {
            path.rewind()
            path.moveTo(side, 0f)
            for (i in irregular.indices) path.lineTo(edge(i) + shift, i * h / 255f)
            path.lineTo(side, h)
            path.close()
            c.withSave {
                clipPath(path)
                drawBitmap(bitmap, 0f, 0f, null)
            }
        }
        val gap = w * if (lights) .058f else .022f
        sheet(first, -w, -gap)
        sheet(second, w * 2f, gap)
        if (lights) return
        fill.style = Paint.Style.STROKE
        fill.strokeJoin = Paint.Join.ROUND
        fill.color = if (night) 0xff83b3bd.toInt() else 0xff1b423f.toInt()
        path.rewind()
        path.moveTo(edge(0), 0f)
        for (i in 1..255) path.lineTo(edge(i), i * h / 255f)
        for (i in 1..8) {
            fill.strokeWidth = w * .024f * i
            fill.alpha = (9 - i) * 4
            c.drawPath(path, fill)
        }
        fill.style = Paint.Style.FILL
        fill.alpha = 255
    }


    private val srcRect = android.graphics.Rect()
    private val dstRect = android.graphics.Rect()

    private fun crossfade(c: Canvas, p: Float) {
        fill.shader = null
        fill.style = Paint.Style.FILL
        fill.alpha = ((1f - p) * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(first, 0f, 0f, fill)
        fill.alpha = (p * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(second, 0f, 0f, fill)
        fill.alpha = 255
    }

    private fun blinds(c: Canvas, p: Float) {
        fill.shader = null
        fill.style = Paint.Style.FILL
        val bands = 10
        val bandH = h / bands
        for (i in 0 until bands) {
            val stagger = i.toFloat() / (bands - 1) * 0.4f
            val t = (p * 1.4f - stagger).coerceIn(0f, 1f)
            val scaleY = kotlin.math.abs(kotlin.math.cos(PI * t).toFloat()).coerceAtLeast(0.06f)
            val top = i * bandH
            val centerY = top + bandH * .5f
            srcRect.set(0, top.toInt(), w.toInt(), (top + bandH).toInt().coerceAtMost(h.toInt()))
            val sh = bandH * scaleY
            val topY = (centerY - sh * .5f).roundToInt().coerceIn(0, h.toInt() - 1)
            val bottomY = (centerY + sh * .5f).roundToInt().coerceIn(topY + 1, h.toInt())
            dstRect.set(0, topY, w.toInt(), bottomY)
            c.drawBitmap(if (t < .5f) first else second, srcRect, dstRect, fill)
            fill.color = if (night) 0x38000000 else 0x26000000
            fill.alpha = (sin(PI * t) * 170).toInt().coerceIn(0, 255)
            c.drawRect(0f, topY.toFloat(), w, bottomY.toFloat(), fill)
            fill.alpha = 255
        }
    }

    private fun wave(c: Canvas, p: Float) {
        fill.shader = null
        fill.style = Paint.Style.FILL
        val strips = 64
        val stripH = h / strips
        val z = sin(PI * p).toFloat()
        for (i in 0 until strips) {
            val u = (i + .5f) / strips
            val ripple = .030f * sin(u * 19f - p * 9f) + .016f * sin(u * 43f + p * 13f)
            val edge = w * (1f - p + ripple * z) * 1.12f - w * .06f
            if (edge <= 0f) continue
            val ex = edge.coerceAtMost(w)
            srcRect.set(0, (i * stripH).toInt(), w.toInt(), ((i + 1) * stripH).toInt().coerceAtMost(h.toInt()))
            dstRect.set(0, (i * stripH).toInt(), ex.toInt().coerceIn(1, w.toInt()), ((i + 1) * stripH).toInt().coerceAtMost(h.toInt()))
            c.drawBitmap(first, srcRect, dstRect, fill)
        }
        // soft specular sheen band along the wave front
        if (z > 0f) {
            fill.color = if (night) 0x3a9fd8f0 else 0x2e7ec4de
            fill.alpha = (z * 95).toInt().coerceIn(0, 255)
            for (i in 0 until strips) {
                val u = (i + .5f) / strips
                val ripple = .030f * sin(u * 19f - p * 9f) + .016f * sin(u * 43f + p * 13f)
                val edge = (w * (1f - p + ripple * z) * 1.12f - w * .06f).coerceIn(0f, w)
                c.drawRect((edge - w * .04f).coerceAtLeast(0f), i * stripH, edge, (i + 1) * stripH, fill)
            }
            fill.alpha = 255
        }
    }

    private val mosaicGrid by lazy {
        val cols = 24
        val rows = (24f * h / w).roundToInt().coerceIn(8, 64)
        fun readPixels(bmp: Bitmap): IntArray {
            val t = Bitmap.createScaledBitmap(bmp, cols, rows, true)
            val px = IntArray(cols * rows)
            t.getPixels(px, 0, cols, 0, 0, cols, rows)
            if (t !== bmp) t.recycle()
            return px
        }
        Triple(cols, rows, readPixels(first) to readPixels(second))
    }

    private fun mosaic(c: Canvas, p: Float) {
        fill.shader = null
        fill.style = Paint.Style.FILL
        val (cols, rows, grids) = mosaicGrid
        val (frontPx, backPx) = grids
        val cw = w / cols
        val ch = h / rows
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val k = row * cols + col
                val hash = ((col * 73 + row * 151) % 97) / 97f
                val threshold = (col.toFloat() / cols) * 0.36f + (row.toFloat() / rows) * 0.32f + hash * 0.24f
                val reveal = ((p * 1.3f - 0.15f - threshold + 0.05f) / 0.10f).coerceIn(0f, 1f)
                val aCol = frontPx[k]
                val bCol = backPx[k]
                val ar = (android.graphics.Color.alpha(aCol) + (android.graphics.Color.alpha(bCol) - android.graphics.Color.alpha(aCol)) * reveal).toInt()
                val rr = (android.graphics.Color.red(aCol) + (android.graphics.Color.red(bCol) - android.graphics.Color.red(aCol)) * reveal).toInt()
                val gg = (android.graphics.Color.green(aCol) + (android.graphics.Color.green(bCol) - android.graphics.Color.green(aCol)) * reveal).toInt()
                val bb = (android.graphics.Color.blue(aCol) + (android.graphics.Color.blue(bCol) - android.graphics.Color.blue(aCol)) * reveal).toInt()
                fill.color = android.graphics.Color.argb(ar, rr, gg, bb)
                c.drawRect(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch, fill)
            }
        }
    }

    private companion object {
        const val ROWS = 52
        val white by lazy { Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) } }
    }
}
